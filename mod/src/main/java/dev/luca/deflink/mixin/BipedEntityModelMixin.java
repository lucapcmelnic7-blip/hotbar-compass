package dev.luca.deflink.mixin;

import dev.luca.deflink.cosmetics.Emotes;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Emotes: after Minecraft poses a player, an emote can move arms, legs and head. */
@Mixin(BipedEntityModel.class)
public abstract class BipedEntityModelMixin {
	@Inject(method = "setAngles(Lnet/minecraft/client/render/entity/state/BipedEntityRenderState;)V", at = @At("TAIL"), require = 0)
	private void deflink$emote(BipedEntityRenderState state, CallbackInfo ci) {
		try {
			if ((Object) this instanceof PlayerEntityModel && state instanceof PlayerEntityRenderState ps) {
				Emotes.apply((BipedEntityModel<?>) (Object) this, ps);
			}
		} catch (Throwable ignored) {
		}
	}
}
