package dev.defynex.purgatory.mixin.client;

import dev.defynex.purgatory.client.ThickFog;
import net.minecraft.client.render.LightmapTextureManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** In the Black Lake and the Hollow the brightness setting does nothing: dark is dark. */
@Mixin(value = LightmapTextureManager.class, priority = 2000)
public abstract class LightmapMixin {
	@ModifyArg(method = "update", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/buffers/Std140Builder;putFloat(F)Lcom/mojang/blaze3d/buffers/Std140Builder;", ordinal = 6))
	private float purgatory$gamma(float gamma) {
		return ThickFog.noGamma() ? 0f : gamma;
	}
}
