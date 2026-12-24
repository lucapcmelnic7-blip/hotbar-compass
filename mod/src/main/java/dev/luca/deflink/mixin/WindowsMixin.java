package dev.luca.deflink.mixin;

import dev.luca.deflink.util.Safe;
import dev.luca.deflink.worlds.Windows;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The camera stands, nothing is drawn yet: the moment to paint what's behind the windows. */
@Mixin(GameRenderer.class)
public abstract class WindowsMixin {
	@Inject(method = "renderWorld", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;updateCameraState(F)V", shift = At.Shift.AFTER), require = 0)
	private void deflink$windows(RenderTickCounter tick, CallbackInfo ci) {
		Safe.run("windows", () -> Windows.paint(tick.getTickProgress(true)));
	}
}
