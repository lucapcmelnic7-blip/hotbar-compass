package dev.defynex.purgatory.mixin.client;

import dev.defynex.purgatory.client.Fade;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.DownloadingTerrainScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While a Purgatory fade covers the screen, the loading screen is just black, so moving between sectors looks seamless. */
@Mixin(DownloadingTerrainScreen.class)
public abstract class LoadingScreenMixin {
	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void purgatory$black(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		if (!Fade.covering()) return;
		ctx.fill(0, 0, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight(), 0xFF000000);
		ci.cancel();
	}

	@Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
	private void purgatory$blackBackground(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		if (!Fade.covering()) return;
		ctx.fill(0, 0, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight(), 0xFF000000);
		ci.cancel();
	}
}
