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
	 * Both sides work it out from the same movement (see {@link Clouds}), so it doesn't rubber-band.
	 */
	public static final class CloudBlock extends Block {
		public static final MapCodec<CloudBlock> CODEC = createCodec(CloudBlock::new);

		public CloudBlock(AbstractBlock.Settings s) { super(s); }

		@Override protected MapCodec<? extends Block> getCodec() { return CODEC; }

		@Override
		protected VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext ctx) {
			if (ctx instanceof net.minecraft.block.EntityShapeContext ec && ec.getEntity() instanceof net.minecraft.entity.player.PlayerEntity p
					&& Clouds.sinking(p) && Math.abs(pos.getX() - dev.defynex.purgatory.gen.Exits.ARRIVE_X) > 7
					&& Math.abs(pos.getZ() - dev.defynex.purgatory.gen.Exits.ARRIVE_Z) > 7) return net.minecraft.util.shape.VoxelShapes.empty();
			return net.minecraft.util.shape.VoxelShapes.fullCube();
		}
	}

	public static final Block CLOUD = register("cloud", s -> new CloudBlock(s.strength(-1, 3_600_000).sounds(BlockSoundGroup.WOOL)
			.pistonBehavior(PistonBehavior.BLOCK).dynamicBounds()));

	public static final Block ROPE = register("rope", s -> new RopeBlock(s.strength(-1, 3_600_000).sounds(BlockSoundGroup.WOOL)
			.nonOpaque().noCollision().pistonBehavior(PistonBehavior.BLOCK)));

	private static Block register(String name, java.util.function.Function<AbstractBlock.Settings, Block> make) {
		Identifier id = Identifier.of(Purgatory.MOD_ID, name);
		Block b = make.apply(AbstractBlock.Settings.create().registryKey(RegistryKey.of(RegistryKeys.BLOCK, id)));
		return Registry.register(Registries.BLOCK, id, b);
	}

	public static void init() {}
}
