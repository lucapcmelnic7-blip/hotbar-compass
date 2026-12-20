package dev.defynex.purgatory.nullbook.mixin;

import dev.defynex.purgatory.nullbook.WormholeManager;
import net.minecraft.block.NetherPortalBlock;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.TeleportTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NetherPortalBlock.class)
public class NetherPortalBlockMixin {
   @Inject(method = "createTeleportTarget", at = @At("HEAD"), cancellable = true)
   private void nullbook$wormhole(ServerWorld level, Entity entity, BlockPos pos, CallbackInfoReturnable<TeleportTarget> cir) {
      WormholeManager.Travel t = WormholeManager.travel(level, entity, pos);
      if (t.linked()) {
         cir.setReturnValue(t.transition());
      }
   }
}
