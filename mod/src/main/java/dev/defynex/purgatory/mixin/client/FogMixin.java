package dev.defynex.purgatory.mixin.client;

import dev.defynex.purgatory.client.ThickFog;
import net.minecraft.client.render.fog.FogRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Purgatory's fog, written last, so mods that strip fog can't strip this one. */
@Mixin(value = FogRenderer.class, priority = 2000)
public abstract class FogMixin {
	@ModifyArgs(method = "applyFog(Lnet/minecraft/client/render/Camera;ILnet/minecraft/client/render/RenderTickCounter;FLnet/minecraft/client/world/ClientWorld;)Lorg/joml/Vector4f;",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/fog/FogRenderer;applyFog(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V"))
	private void purgatory$fog(Args a) {
		float[] f = ThickFog.get();
		if (f == null) return;
		if (f[2] >= 0) a.set(2, new Vector4f(f[2], f[3], f[4], 1f));
		a.set(3, f[0]);
		a.set(4, f[1]);
		float rd = a.get(6);
		if (rd > f[1] * 1.5f) { a.set(5, f[1]); a.set(6, f[1] * 1.5f); }
		a.set(7, f[1]);
		a.set(8, f[1]);
	}
}
