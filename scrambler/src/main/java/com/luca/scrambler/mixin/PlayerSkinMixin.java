package com.luca.scrambler.mixin;

import com.luca.scrambler.ScramblerClient;
import com.luca.scrambler.TextureShuffle;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Skins: in Everything/Chaos mode every player wears a random other skin (or a zombie's). */
@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerSkinMixin {
    @Inject(method = "getTexture", at = @At("RETURN"), cancellable = true, require = 0)
    private void scrambler$skin(CallbackInfoReturnable<Identifier> cir) {
        if (ScramblerClient.seed == 0 || ScramblerClient.mode == 0) return;
        Identifier id = cir.getReturnValue();
        if (id == null || TextureShuffle.SKINS.contains(id)) return; // already swapped (or a default skin)
        cir.setReturnValue(TextureShuffle.skinFor(id, ScramblerClient.seed));
    }
}
