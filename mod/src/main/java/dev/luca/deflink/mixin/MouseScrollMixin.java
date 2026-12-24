package dev.luca.deflink.mixin;

import dev.luca.deflink.browser.BrowserHud;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Mouse wheel scrolls the world browser screen while your crosshair is on it (when that option is on). */
@Mixin(Mouse.class)
public class MouseScrollMixin {
	@Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true, require = 0)
	private void deflink$scroll(long window, double horizontal, double vertical, CallbackInfo ci) {
		try {
			if (dev.luca.deflink.worlds.Windows.scroll(vertical) || BrowserHud.aimScroll(vertical)) ci.cancel();
		} catch (Throwable ignored) {}
	}
}
