package dev.defynex.purgatory.mixin.client;

import com.llamalad7.mixinextras.sugar.Local;
import dev.defynex.purgatory.client.FogPass;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Purgatory's fog goes on as soon as the world is drawn, before the hand and the HUD. */
@Mixin(GameRenderer.class)
public abstract class WorldFogMixin {
	@Inject(method = "renderWorld", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
			target = "Lnet/minecraft/client/render/WorldRenderer;render(Lnet/minecraft/client/util/ObjectAllocator;Lnet/minecraft/client/render/RenderTickCounter;ZLnet/minecraft/client/render/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V"))
	private void purgatory$fog(RenderTickCounter counter, CallbackInfo ci, @Local(ordinal = 0) Matrix4f projection) {
		FogPass.render(projection);
	}
}
