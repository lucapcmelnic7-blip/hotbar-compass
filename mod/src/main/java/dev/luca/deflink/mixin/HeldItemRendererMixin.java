package dev.luca.deflink.mixin;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.shield.ShieldTint;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Colour, transparency, offset and size for YOUR shield in first person. */
@Mixin(HeldItemRenderer.class)
public abstract class HeldItemRendererMixin {
	@Unique
	private static boolean deflink$inside = false;

	@Inject(
			method = "renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemDisplayContext;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;I)V",
			at = @At("HEAD"),
			cancellable = true
	)
	private void deflink$customShield(LivingEntity entity, ItemStack stack, ItemDisplayContext context,
			MatrixStack matrices, OrderedRenderCommandQueue queue, int light, CallbackInfo ci) {
		if (deflink$inside) return;
		Config cfg = Config.get();
		if (!cfg.shieldEnabled || !stack.isOf(Items.SHIELD) || !context.isFirstPerson()) return;
		if (entity != MinecraftClient.getInstance().player) return;

		float alpha = 1f - Math.max(0f, Math.min(0.9f, cfg.shieldTransparency));
		int argb = ((int) (alpha * 255) << 24) | (cfg.shieldColor & 0xFFFFFF);
		float side = context.isLeftHand() ? -1f : 1f;
		float scale = Math.max(0.3f, Math.min(2f, cfg.shieldScale));

		deflink$inside = true;
		matrices.push();
		try {
			matrices.translate(cfg.shieldOffsetX * side, cfg.shieldOffsetY, cfg.shieldOffsetZ);
			matrices.scale(scale, scale, scale);
			((HeldItemRendererInvoker) (Object) this).deflink$renderItem(entity, stack, context, matrices,
					ShieldTint.wrap(queue, argb), light);
		} finally {
			matrices.pop();
			deflink$inside = false;
		}
		ci.cancel();
	}
}
