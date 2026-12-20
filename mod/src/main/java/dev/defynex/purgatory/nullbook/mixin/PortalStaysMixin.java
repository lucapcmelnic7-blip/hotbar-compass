package dev.defynex.purgatory.nullbook.mixin;

import dev.defynex.purgatory.nullbook.WormholeManager;
import net.minecraft.block.BlockState;
import net.minecraft.block.NetherPortalBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import net.minecraft.world.WorldView;
import net.minecraft.world.tick.ScheduledTickView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NetherPortalBlock.class)
public abstract class PortalStaysMixin {
   @Inject(method = "getStateForNeighborUpdate", at = @At("HEAD"), cancellable = true)
   private void nullbook$keep(
      BlockState state,
      WorldView level,
      ScheduledTickView ticks,
      BlockPos pos,
      Direction dir,
      BlockPos neighborPos,
      BlockState neighbor,
      Random random,
      CallbackInfoReturnable<BlockState> cir
   ) {
      if (level instanceof World l && !l.isClient() && WormholeManager.linkAt(l, pos) != null) {
         cir.setReturnValue(state);
      }
   }
}
