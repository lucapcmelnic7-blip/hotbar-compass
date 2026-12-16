package dev.luca.deflink.mixin;

import dev.luca.deflink.cosmetics.Cosmetics;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.PlayerLikeEntity;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.AssetInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

/** Deflink capes: drawn as cloth by the cosmetics layer instead of Minecraft's flat cape. */
@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerEntityRendererMixin {
	@Inject(method = "updateRenderState(Lnet/minecraft/entity/PlayerLikeEntity;Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;F)V",
			at = @At("TAIL"), require = 0)
	private void deflink$cape(PlayerLikeEntity entity, PlayerEntityRenderState state, float tickProgress, CallbackInfo ci) {
		try {
			if (!(entity instanceof AbstractClientPlayerEntity p)) return;
			int oc = dev.luca.deflink.cosmetics.BodyFx.outline(p);
			if (oc != 0 && state.outlineColor == 0) state.outlineColor = oc;
			AssetInfo.TextureAsset cape = Cosmetics.capeFor(p.getUuid());
			if (cape == null || !p.isModelPartVisible(net.minecraft.entity.player.PlayerModelPart.CAPE)) {
				dev.luca.deflink.cosmetics.ClothCape.CAPES.remove(state.id);
				return;
			}
			// Deflink draws its own cloth cape; hide the flat vanilla one
			dev.luca.deflink.cosmetics.ClothCape.CAPES.put(state.id, cape.texturePath());
			state.capeVisible = false;
		} catch (Throwable ignored) {
			// never break player rendering over a cosmetic
		}
	}
}
