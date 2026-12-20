package dev.defynex.purgatory.gen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.defynex.purgatory.Sector;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.source.BiomeAccess;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.Blender;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.noise.NoiseConfig;

import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * The generator for every Purgatory sector: fills each new chunk straight from the sector's
 * {@link Terrain} while the chunk is still being made (no block updates, no lag), forever in every direction.
 */
public final class SectorGenerator extends ChunkGenerator {
	public static final MapCodec<SectorGenerator> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			BiomeSource.CODEC.fieldOf("biome_source").forGetter(g -> g.biomeSource),
			Codec.STRING.fieldOf("sector").forGetter(g -> g.sector.id),
			Codec.LONG.optionalFieldOf("seed", 7_310_517L).forGetter(g -> g.seed)
	).apply(i, SectorGenerator::new));

	public final Sector sector;
	public final long seed;
	private final Terrain terrain;

	public SectorGenerator(BiomeSource biomes, String sector, long seed) {
		super(biomes);
		Sector s = Sector.byId(sector);
		this.sector = s == null ? Sector.LAKE : s;
		this.seed = seed;
		this.terrain = this.sector.terrain();
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> getCodec() { return CODEC; }

	@Override
	public CompletableFuture<Chunk> populateNoise(Blender blender, NoiseConfig noise, StructureAccessor structures, Chunk chunk) {
		ChunkPos cp = chunk.getPos();
		Terrain.Col col = new Terrain.Col(chunk);
		for (int dx = 0; dx < 16; dx++) {
			for (int dz = 0; dz < 16; dz++) {
				col.lx = dx;
				col.lz = dz;
				terrain.column(col, seed, cp.getStartX() + dx, cp.getStartZ() + dz);
				note(col, cp.getStartX() + dx, cp.getStartZ() + dz);
			}
		}
		Heightmap.populateHeightmaps(chunk, EnumSet.of(Heightmap.Type.WORLD_SURFACE_WG, Heightmap.Type.OCEAN_FLOOR_WG,
				Heightmap.Type.MOTION_BLOCKING, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, Heightmap.Type.WORLD_SURFACE, Heightmap.Type.OCEAN_FLOOR));
		return CompletableFuture.completedFuture(chunk);
	}

	private int[] notePos;

	/** The Author's lectern on a small plinth, with room cleared around it. */
	private void note(Terrain.Col c, int x, int z) {
		if (notePos == null) notePos = dev.defynex.purgatory.Notes.pos(sector, seed);
		double d = Terrain.dist(x, z, notePos[0], notePos[1]);
		if (d > 4.5) return;
		int base;
		net.minecraft.block.BlockState stone;
		switch (sector) {
			case LAKE -> { base = dev.defynex.purgatory.gen.terrain.LakeTerrain.WATER + 1; stone = net.minecraft.block.Blocks.SMOOTH_BASALT.getDefaultState(); }
			case MOUNTAIN -> { int s = dev.defynex.purgatory.gen.terrain.MountainTerrain.surface(seed, notePos[0], notePos[1]); base = s > 0 ? s : 178; stone = net.minecraft.block.Blocks.STONE.getDefaultState(); }
			case FOREST -> { base = dev.defynex.purgatory.gen.terrain.ForestTerrain.ground(seed, notePos[0], notePos[1]); stone = net.minecraft.block.Blocks.MOSSY_COBBLESTONE.getDefaultState(); }
			case HOLLOW -> { base = dev.defynex.purgatory.gen.terrain.HollowTerrain.FLOOR + 1; stone = net.minecraft.block.Blocks.DEEPSLATE_TILES.getDefaultState(); }
			case CAVES -> { base = dev.defynex.purgatory.gen.terrain.CaveTerrain.noteFloor(seed); stone = net.minecraft.block.Blocks.STONE_BRICKS.getDefaultState(); }
			case ASH -> { base = dev.defynex.purgatory.gen.terrain.AshTerrain.ground(seed, notePos[0], notePos[1]); stone = net.minecraft.block.Blocks.TUFF_BRICKS.getDefaultState(); }
			case SKY -> { base = dev.defynex.purgatory.gen.terrain.SkyTerrain.CLOUD; stone = net.minecraft.block.Blocks.CALCITE.getDefaultState(); }
			default -> { base = dev.defynex.purgatory.gen.terrain.LavaTerrain.TOP; stone = net.minecraft.block.Blocks.POLISHED_BLACKSTONE.getDefaultState(); }
		}
		boolean deep = sector == Sector.LAKE || sector == Sector.MOUNTAIN || sector == Sector.LAVA;
		if (d <= 2.3) c.fill(deep ? base - 30 : base - 3, base, stone);
		if (sector == Sector.HOLLOW || sector == Sector.CAVES || sector == Sector.FOREST || sector == Sector.ASH) c.fill(base + 1, base + 6, Terrain.AIR);
		else if (d <= 2.3) c.fill(base + 1, base + 4, Terrain.AIR);
		if (x == notePos[0] && z == notePos[1]) c.set(base + 1, net.minecraft.block.Blocks.LECTERN.getDefaultState());
	}

	/** Structures ask this: the real height for each heightmap type (the ocean floor ignores water, and so on). */
	@Override
	public int getHeight(int x, int z, Heightmap.Type type, HeightLimitView world, NoiseConfig noise) {
		BlockState[] states = new BlockState[256];
		Terrain.Col c = new Terrain.Col(states);
		terrain.column(c, seed, x, z);
		note(c, x, z);
		var pred = type.getBlockPredicate();
		for (int y = 255; y >= 0; y--) {
			BlockState s = states[y] == null ? Terrain.AIR : states[y];
			if (pred.test(s)) return y + 1;
		}
		return 0;
	}

	@Override
	public VerticalBlockSample getColumnSample(int x, int z, HeightLimitView world, NoiseConfig noise) {
		BlockState[] states = new BlockState[256];
		Terrain.Col c = new Terrain.Col(states);
		terrain.column(c, seed, x, z);
		note(c, x, z);
		for (int i = 0; i < states.length; i++) if (states[i] == null) states[i] = Terrain.AIR;
		return new VerticalBlockSample(0, states);
	}

	/** Vanilla's features first (trees, ice, dripstone...), then the hand-made builds. */
	@Override
	public void generateFeatures(net.minecraft.world.StructureWorldAccess world, Chunk chunk, StructureAccessor structures) {
		super.generateFeatures(world, chunk, structures);
		try {
			if (sector == Sector.FOREST) Giants.place(world, chunk, this);
			if (sector == Sector.CAVES) {
				Terrain.Col col = new Terrain.Col(chunk);
				var cp = chunk.getPos();
				for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) {
					col.lx = dx; col.lz = dz;
					dev.defynex.purgatory.gen.terrain.CaveTerrain.reshaft(col, seed, cp.getStartX() + dx, cp.getStartZ() + dz);
				}
			}
			Builds.place(world, chunk, this);
			Supplies.fill(world, chunk, seed);
			if (sector == Sector.FOREST) {
				Settle.chunk(world, chunk);
				// the arrival is always a small clearing: nothing grows where you appear
				var cp = chunk.getPos();
				var m = new net.minecraft.util.math.BlockPos.Mutable();
				for (int x = cp.getStartX(); x < cp.getStartX() + 16; x++) for (int z = cp.getStartZ(); z < cp.getStartZ() + 16; z++) {
					if (Terrain.dist(x + 0.5, z + 0.5, Exits.ARRIVE_X + 0.5, Exits.ARRIVE_Z + 0.5) > 4.5) continue;
					int g = dev.defynex.purgatory.gen.terrain.ForestTerrain.ground(seed, x, z);
					for (int y = g + 1; y <= g + 40; y++) {
						var st = world.getBlockState(m.set(x, y, z));
						if (st.isIn(net.minecraft.registry.tag.BlockTags.LOGS) || st.isIn(net.minecraft.registry.tag.BlockTags.LEAVES)
								|| st.isOf(net.minecraft.block.Blocks.PALE_HANGING_MOSS) || st.isOf(net.minecraft.block.Blocks.CREAKING_HEART))
							world.setBlockState(m, net.minecraft.block.Blocks.AIR.getDefaultState(), 2);
					}
				}
			}
		} catch (RuntimeException ex) {
			dev.defynex.purgatory.Purgatory.LOGGER.error("Purgatory: builds failed in {}", chunk.getPos(), ex);
		}
	}

	private BlockState[] sample(int x, int z) {
		BlockState[] states = new BlockState[256];
		terrain.column(new Terrain.Col(states), seed, x, z);
		return states;
	}

	private static boolean solid(BlockState s) { return s != null && !s.isAir() && s.getFluidState().isEmpty(); }

	/** The top of the ground here (water and lava don't count), or 0. */
	int ground(int x, int z) {
		BlockState[] s = sample(x, z);
		for (int y = 255; y > 0; y--) if (solid(s[y]) && !s[y].isOf(net.minecraft.block.Blocks.SNOW) && !(s[y].getBlock() instanceof net.minecraft.block.PlantBlock)) return y + 1;
		return 0;
	}

	/** The Hollow: the first open air above the cave floor, or -1 where the cave is too low here. */
	int caveFloor(int x, int z) {
		BlockState[] s = sample(x, z);
		int lo = sector == Sector.CAVES ? 16 : dev.defynex.purgatory.gen.terrain.HollowTerrain.FLOOR;
		int hi = sector == Sector.CAVES ? dev.defynex.purgatory.gen.terrain.CaveTerrain.TOP - 30 : dev.defynex.purgatory.gen.terrain.HollowTerrain.CEIL - 20;
		for (int y = lo; y < hi; y++) {
			if (!solid(s[y]) && solid(s[y - 1])) {
				int h = 0;
				while (y + h < 255 && !solid(s[y + h])) h++;
				if (h >= (sector == Sector.CAVES ? 14 : 24)) return y;
				if (sector != Sector.CAVES) return -1;
			}
		}
		return -1;
	}

	/** The Inverted Sky: the bottom of the hanging land. */
	int underside(int x, int z) { return dev.defynex.purgatory.gen.terrain.SkyTerrain.under(seed, x, z); }

	@Override public void carve(ChunkRegion region, long s, NoiseConfig noise, BiomeAccess biomes, StructureAccessor structures, Chunk chunk) {}
	@Override public void buildSurface(ChunkRegion region, StructureAccessor structures, NoiseConfig noise, Chunk chunk) {}
	@Override public void populateEntities(ChunkRegion region) {}
	@Override public int getWorldHeight() { return 256; }
	@Override public int getSeaLevel() { return terrain.sea(); }
	@Override public int getMinimumY() { return 0; }
	@Override public void appendDebugHudText(List<String> text, NoiseConfig noise, BlockPos pos) { text.add("Purgatory: " + sector.id); }
}
