package dev.luca.deflink.mixin;

import dev.luca.deflink.cosmetics.Emotes;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Emotes that move the whole body: backflips, sitting, lying down, spinning. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
	@Inject(method = "setupTransforms", at = @At("TAIL"), require = 0)
	private void deflink$emoteBody(LivingEntityRenderState state, MatrixStack matrices, float bodyYaw, float baseHeight, CallbackInfo ci) {
		try {
			if (!(state instanceof PlayerEntityRenderState ps)) return;
			float[] r = Emotes.root(ps.id);
			if (r == null) return;
			matrices.translate(0, r[0], 0);
			if (r[2] != 0) matrices.multiply(new Quaternionf().rotationY((float) Math.toRadians(r[2])));
			if (r[1] != 0) {
				// flip the whole body around its middle
				matrices.translate(0, 0.9, 0);
				matrices.multiply(new Quaternionf().rotationX((float) Math.toRadians(r[1])));
				matrices.translate(0, -0.9, 0);
			}
			if (r[3] != 0 || r[4] != 0) {
				// bend / lean at the hips (the legs are turned back by the emote so they stay planted)
				matrices.translate(0, 0.75, 0);
				if (r[3] != 0) matrices.multiply(new Quaternionf().rotationX((float) Math.toRadians(r[3])));
				if (r[4] != 0) matrices.multiply(new Quaternionf().rotationZ((float) Math.toRadians(r[4])));
				matrices.translate(0, -0.75, 0);
			}
		} catch (Throwable ignored) {
		}
	}
}
