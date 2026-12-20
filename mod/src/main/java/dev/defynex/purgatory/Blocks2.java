package dev.defynex.purgatory;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

/** Purgatory's own blocks. */
public final class Blocks2 {
	private Blocks2() {}

	/** A hanging rope: no collision, climbable (block tag minecraft:climbable), unbreakable for players. */
	public static final class RopeBlock extends Block {
		public static final MapCodec<RopeBlock> CODEC = createCodec(RopeBlock::new);
		private static final VoxelShape SHAPE = Block.createCuboidShape(6.5, 0, 6.5, 9.5, 16, 9.5);

		public RopeBlock(AbstractBlock.Settings s) { super(s); }

		@Override protected MapCodec<? extends Block> getCodec() { return CODEC; }

		@Override
		protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext ctx) { return SHAPE; }

		@Override
		protected VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext ctx) {
			return net.minecraft.util.shape.VoxelShapes.empty();
		}
	}

	/**
	 * Cloud: solid while you keep moving. Stand still for 1.5 seconds and it lets you through.
	 * The server decides when, and tells the client (see {@link Clouds}), so both always agree.
	 */
	public static final class CloudBlock extends Block {
		public static final MapCodec<CloudBlock> CODEC = createCodec(CloudBlock::new);

		public CloudBlock(AbstractBlock.Settings s) { super(s); }

		@Override protected MapCodec<? extends Block> getCodec() { return CODEC; }

		@Override
		protected VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext ctx) {
			if (ctx instanceof net.minecraft.block.EntityShapeContext ec && ec.getEntity() instanceof net.minecraft.entity.player.PlayerEntity p
					&& Clouds.sinking(p)) return net.minecraft.util.shape.VoxelShapes.empty();
			return net.minecraft.util.shape.VoxelShapes.fullCube();
		}

		/** Drawn by the client as soft puffs instead (see client.CloudPuffs). */
		@Override protected net.minecraft.block.BlockRenderType getRenderType(BlockState state) { return net.minecraft.block.BlockRenderType.INVISIBLE; }
	}

	/** The cloud sea's mist, likewise drawn as puffs. */
	public static final class MistBlock extends Block {
		public static final MapCodec<MistBlock> CODEC = createCodec(MistBlock::new);
		public MistBlock(AbstractBlock.Settings s) { super(s); }
		@Override protected MapCodec<? extends Block> getCodec() { return CODEC; }
		@Override protected net.minecraft.block.BlockRenderType getRenderType(BlockState state) { return net.minecraft.block.BlockRenderType.INVISIBLE; }
	}

	public static final Block CLOUD = register("cloud", s -> new CloudBlock(s.strength(-1, 3_600_000).sounds(BlockSoundGroup.WOOL).nonOpaque()
			.luminance(st -> 13).pistonBehavior(PistonBehavior.BLOCK).dynamicBounds()));

	/** The darker underside of a cloud: the same cloud, only in its own shadow. */
	public static final Block CLOUD_SHADE = register("cloud_shade", s -> new CloudBlock(s.strength(-1, 3_600_000).sounds(BlockSoundGroup.WOOL).nonOpaque()
			.luminance(st -> 8).pistonBehavior(PistonBehavior.BLOCK).dynamicBounds()));

	/** The sea of cloud below the Ridge: it looks solid and holds nothing. */
	public static final Block MIST = register("mist", s -> new MistBlock(s.strength(-1, 3_600_000).sounds(BlockSoundGroup.WOOL).nonOpaque()
			.noCollision().suffocates((st, w, p) -> false).blockVision((st, w, p) -> false).pistonBehavior(PistonBehavior.BLOCK)));

	/**
	 * The Black Lake below its surface: water you can swim and drown in, but it lets no light and no sight through.
	 * The only water above it is the surface layer.
	 */
	public static final class BlackWaterBlock extends Block implements net.minecraft.block.Waterloggable {
		public static final MapCodec<BlackWaterBlock> CODEC = createCodec(BlackWaterBlock::new);
		public BlackWaterBlock(AbstractBlock.Settings s) { super(s); }
		@Override protected MapCodec<? extends Block> getCodec() { return CODEC; }
		@Override protected net.minecraft.fluid.FluidState getFluidState(BlockState st) { return net.minecraft.fluid.Fluids.WATER.getStill(false); }
		@Override protected VoxelShape getCollisionShape(BlockState st, BlockView w, BlockPos pos, ShapeContext ctx) {
			return net.minecraft.util.shape.VoxelShapes.empty();
		}
		@Override public boolean tryFillWithFluid(net.minecraft.world.WorldAccess w, BlockPos pos, BlockState st, net.minecraft.fluid.FluidState f) { return false; }
		@Override public net.minecraft.item.ItemStack tryDrainFluid(net.minecraft.entity.LivingEntity e, net.minecraft.world.WorldAccess w, BlockPos pos, BlockState st) {
			return net.minecraft.item.ItemStack.EMPTY;
		}
	}

	public static final Block BLACK_WATER = register("black_water", s -> new BlackWaterBlock(s.strength(-1, 3_600_000).sounds(BlockSoundGroup.WET_GRASS)
			.noCollision().suffocates((st, w, p) -> false).blockVision((st, w, p) -> true).pistonBehavior(PistonBehavior.BLOCK).dropsNothing()));

	/** Grass seen from below: a grass block turned over (its look comes from the block model, rotated). */
	public static final Block INVERTED_GRASS = register("inverted_grass", s -> new Block(world(s, BlockSoundGroup.GRASS)));

	/** Plants growing down from the land overhead: grass, ferns, flowers, dry bushes. */
	public static final class HangingPlantBlock extends Block {
		public static final MapCodec<HangingPlantBlock> CODEC = createCodec(HangingPlantBlock::new);
		public static final net.minecraft.state.property.IntProperty KIND = net.minecraft.state.property.IntProperty.of("kind", 0, 7);
		private static final VoxelShape SHAPE = Block.createCuboidShape(2, 3, 2, 14, 16, 14);
		public HangingPlantBlock(AbstractBlock.Settings s) { super(s); setDefaultState(getStateManager().getDefaultState().with(KIND, 0)); }
		@Override protected MapCodec<? extends Block> getCodec() { return CODEC; }
		@Override protected void appendProperties(net.minecraft.state.StateManager.Builder<Block, BlockState> b) { b.add(KIND); }
		@Override protected VoxelShape getOutlineShape(BlockState st, BlockView w, BlockPos pos, ShapeContext ctx) { return SHAPE; }
		@Override protected VoxelShape getCollisionShape(BlockState st, BlockView w, BlockPos pos, ShapeContext ctx) {
			return net.minecraft.util.shape.VoxelShapes.empty();
		}
	}

	public static final Block HANGING_PLANT = register("hanging_plant", s -> new HangingPlantBlock(world(s, BlockSoundGroup.GRASS)
			.noCollision().nonOpaque().replaceable().offset(AbstractBlock.OffsetType.XZ)));

	public static final Block ROPE = register("rope", s -> new RopeBlock(s.strength(-1, 3_600_000).sounds(BlockSoundGroup.WOOL)
			.nonOpaque().noCollision().pistonBehavior(PistonBehavior.BLOCK)));

	/** Ash in layers, like snow: lets the dunes slope smoothly instead of in steps. Never melts or spreads. */
	public static final class AshLayerBlock extends Block {
		public static final MapCodec<AshLayerBlock> CODEC = createCodec(AshLayerBlock::new);
		public static final net.minecraft.state.property.IntProperty LAYERS = net.minecraft.state.property.Properties.LAYERS;
		private static final VoxelShape[] SHAPES = new VoxelShape[9];
		static { for (int i = 0; i <= 8; i++) SHAPES[i] = Block.createCuboidShape(0, 0, 0, 16, i * 2, 16); }

		public AshLayerBlock(AbstractBlock.Settings s) {
			super(s);
			setDefaultState(getStateManager().getDefaultState().with(LAYERS, 1));
		}
		@Override protected MapCodec<? extends Block> getCodec() { return CODEC; }
		@Override protected void appendProperties(net.minecraft.state.StateManager.Builder<Block, BlockState> b) { b.add(LAYERS); }
		@Override protected VoxelShape getOutlineShape(BlockState st, BlockView w, BlockPos pos, ShapeContext ctx) { return SHAPES[st.get(LAYERS)]; }
		@Override protected VoxelShape getCollisionShape(BlockState st, BlockView w, BlockPos pos, ShapeContext ctx) { return SHAPES[st.get(LAYERS) - 1]; }
		@Override protected boolean hasSidedTransparency(BlockState st) { return true; }
	}

	private static AbstractBlock.Settings world(AbstractBlock.Settings s, BlockSoundGroup sound) {
		return s.strength(-1, 3_600_000).sounds(sound).pistonBehavior(PistonBehavior.BLOCK);
	}

	public static final Block ASH_LAYER = register("ash_layer", s -> new AshLayerBlock(world(s, BlockSoundGroup.SAND).replaceable().nonOpaque()));

	private static Block register(String name, java.util.function.Function<AbstractBlock.Settings, Block> make) {
		Identifier id = Identifier.of(Purgatory.MOD_ID, name);
		Block b = make.apply(AbstractBlock.Settings.create().registryKey(RegistryKey.of(RegistryKeys.BLOCK, id)));
		return Registry.register(Registries.BLOCK, id, b);
	}

	public static void init() {}
}
