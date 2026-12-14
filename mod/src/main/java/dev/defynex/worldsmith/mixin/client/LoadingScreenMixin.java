package dev.defynex.worldsmith.mixin.client;

import dev.defynex.worldsmith.client.Fade;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.world.LevelLoadingScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While a fade covers the screen, the loading screen is plain black. */
@Mixin(LevelLoadingScreen.class)
public abstract class LoadingScreenMixin {
	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void worldsmith$black(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		if (!Fade.covering()) return;
		ctx.fill(0, 0, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight(), 0xFF000000);
		ci.cancel();
	}

	@Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
	private void worldsmith$blackBg(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		if (!Fade.covering()) return;
		ctx.fill(0, 0, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight(), 0xFF000000);
		ci.cancel();
	}
}
