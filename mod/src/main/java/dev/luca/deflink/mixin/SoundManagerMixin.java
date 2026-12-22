package dev.luca.deflink.mixin;

import dev.luca.deflink.sound.CustomSounds;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundManager;
import net.minecraft.client.sound.SoundSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Swaps the totem / shield break / mace sounds for your uploaded files. */
@Mixin(SoundManager.class)
public abstract class SoundManagerMixin {
	@Inject(
			method = "play(Lnet/minecraft/client/sound/SoundInstance;)Lnet/minecraft/client/sound/SoundSystem$PlayResult;",
			at = @At("HEAD"),
			cancellable = true
	)
	private void deflink$replaceSound(SoundInstance sound, CallbackInfoReturnable<SoundSystem.PlayResult> cir) {
		try {
			dev.luca.deflink.team.Events.onSound(sound);
			if (CustomSounds.tryReplace(sound)) cir.setReturnValue(SoundSystem.PlayResult.STARTED);
		} catch (Throwable ignored) {
			// a sound must never stop the game
		}
	}
}
