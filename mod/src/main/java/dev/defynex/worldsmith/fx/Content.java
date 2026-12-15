package dev.defynex.worldsmith.fx;

import dev.defynex.worldsmith.Worldsmith;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;

/** The wand, the invisible marker block and the creative tab. */
public final class Content {
	private Content() {}

	public static Item WAND;
	public static Item BRUSH;
	public static Block MARKER;
	public static Item MARKER_ITEM;

	/** Invisible, walk-through, only selectable while you hold the wand or a marker. */
	public static class MarkerBlock extends Block {
		private static final VoxelShape SHAPE = Block.createCuboidShape(4, 4, 4, 12, 12, 12);

		public MarkerBlock(AbstractBlock.Settings s) { super(s); }

		@Override
		protected BlockRenderType getRenderType(BlockState state) { return BlockRenderType.INVISIBLE; }

		@Override
		protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext ctx) {
			return ctx.isHolding(WAND) || ctx.isHolding(MARKER_ITEM) ? SHAPE : VoxelShapes.empty();
		}

		@Override
		protected VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext ctx) {
			return VoxelShapes.empty();
		}
	}

	public static void register() {
		Identifier wandId = Identifier.of(Worldsmith.MOD_ID, "wand"), markerId = Identifier.of(Worldsmith.MOD_ID, "marker");
		RegistryKey<Item> wandKey = RegistryKey.of(RegistryKeys.ITEM, wandId);
		WAND = Registry.register(Registries.ITEM, wandKey, new Item(new Item.Settings().registryKey(wandKey).maxCount(1)));
		RegistryKey<Item> brushKey = RegistryKey.of(RegistryKeys.ITEM, Identifier.of(Worldsmith.MOD_ID, "brush"));
		BRUSH = Registry.register(Registries.ITEM, brushKey, new Item(new Item.Settings().registryKey(brushKey).maxCount(1)));
		RegistryKey<Block> mk = RegistryKey.of(RegistryKeys.BLOCK, markerId);
		MARKER = Registry.register(Registries.BLOCK, mk, new MarkerBlock(AbstractBlock.Settings.create().registryKey(mk)
				.noCollision().nonOpaque().dropsNothing().strength(-1f, 3600000f).pistonBehavior(PistonBehavior.BLOCK)));
		RegistryKey<Item> mik = RegistryKey.of(RegistryKeys.ITEM, markerId);
		MARKER_ITEM = Registry.register(Registries.ITEM, mik, new BlockItem(MARKER, new Item.Settings().registryKey(mik).useBlockPrefixedTranslationKey()));
		RegistryKey<ItemGroup> gk = RegistryKey.of(RegistryKeys.ITEM_GROUP, Identifier.of(Worldsmith.MOD_ID, "tools"));
		Registry.register(Registries.ITEM_GROUP, gk, FabricItemGroup.builder()
				.icon(() -> new ItemStack(WAND))
				.displayName(Text.translatable("itemGroup.worldsmith.tools"))
				.entries((ctx, entries) -> { entries.add(WAND); entries.add(BRUSH); entries.add(MARKER_ITEM); })
				.build());
	}
}
