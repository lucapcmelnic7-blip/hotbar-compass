package com.luca.scrambler.mixin;

import com.luca.scrambler.ScramblerClient;
import net.minecraft.client.resource.language.TranslationStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/** Item names: "item.minecraft.diamond" shows the text of some other random item. */
@Mixin(TranslationStorage.class)
public abstract class TranslationStorageMixin {
    @Shadow @Final private Map<String, String> translations;

    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private void scrambler$swapName(String key, String fallback, CallbackInfoReturnable<String> cir) {
        if (ScramblerClient.seed == 0) return;
        String other = ScramblerClient.nameMap.get(key);
        if (other == null) return;
        String text = translations.get(other);
        if (text != null) cir.setReturnValue(text);
    }
}
