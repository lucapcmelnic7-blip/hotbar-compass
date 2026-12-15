package dev.luca.deflink.mixin;

import dev.luca.deflink.team.RemoteControl;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While a teammate controls this game, act as if its window had focus: otherwise an unattended PC (a host left
 * running) refuses to grab the mouse and turns their clicks into nothing.
 */
@Mixin(MinecraftClient.class)
public class WindowFocusMixin {
	@Inject(method = "isWindowFocused", at = @At("HEAD"), cancellable = true)
	private void deflink$focusWhileControlled(CallbackInfoReturnable<Boolean> cir) {
		if (RemoteControl.isControlled()) cir.setReturnValue(true);
	}
}
