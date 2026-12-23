package dev.luca.deflink.mixin;

import dev.luca.deflink.pvp.Fights;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Blocks placed and blown up during a fight, so the 3D replay can show them; and in the training room, so the arena can be healed. */
@Mixin(World.class)
public class WorldMixin {
	@Inject(method = "setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;II)Z", at = @At("HEAD"), require = 0)
	private void deflink$block(BlockPos pos, BlockState state, int flags, int depth, CallbackInfoReturnable<Boolean> ci) {
		if (!((World) (Object) this).isClient()) { dev.luca.deflink.pvp.train.Training.changed((World) (Object) this, pos); return; }
		if (Fights.recording() && ((World) (Object) this).isClient()) Fights.onBlock((World) (Object) this, pos, state);
	}
}
