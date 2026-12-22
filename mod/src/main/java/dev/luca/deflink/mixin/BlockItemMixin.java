package dev.luca.deflink.mixin;

import dev.luca.deflink.team.Docs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.util.ActionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Counts the blocks I place, for the weekly "Builder" award. */
@Mixin(BlockItem.class)
public abstract class BlockItemMixin {
	@Inject(method = "place(Lnet/minecraft/item/ItemPlacementContext;)Lnet/minecraft/util/ActionResult;", at = @At("RETURN"))
	private void deflink$placed(ItemPlacementContext context, CallbackInfoReturnable<ActionResult> cir) {
		if (context.getWorld().isClient() && cir.getReturnValue().isAccepted() && context.getPlayer() == MinecraftClient.getInstance().player) Docs.count("placed", 1);
	}
}
