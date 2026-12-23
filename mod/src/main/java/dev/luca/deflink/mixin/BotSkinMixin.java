package dev.luca.deflink.mixin;

import com.mojang.authlib.GameProfile;
import dev.luca.deflink.pvp.BotSkins;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.entity.player.SkinTextures;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The training bots wear their own skins. */
@Mixin(PlayerListEntry.class)
public class BotSkinMixin {
	@Shadow @Final private GameProfile profile;

	@Inject(method = "getSkinTextures", at = @At("HEAD"), cancellable = true, require = 0)
	private void deflink$bot(CallbackInfoReturnable<SkinTextures> ci) {
		SkinTextures s = BotSkins.of(profile.id());
		if (s != null) ci.setReturnValue(s);
	}
}
