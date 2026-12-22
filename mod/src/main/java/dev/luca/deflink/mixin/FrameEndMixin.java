package dev.luca.deflink.mixin;

import dev.luca.deflink.DeflinkClient;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The whole picture is drawn (world, HUD and menus): the moment to share the screen, also with the HUD hidden (F1). */
@Mixin(GameRenderer.class)
public abstract class FrameEndMixin {
	@Inject(method = "render(Lnet/minecraft/client/render/RenderTickCounter;Z)V", at = @At("RETURN"))
	private void deflink$frameDone(RenderTickCounter tickCounter, boolean tick, CallbackInfo ci) {
		DeflinkClient.frameEnd();
	}
}
