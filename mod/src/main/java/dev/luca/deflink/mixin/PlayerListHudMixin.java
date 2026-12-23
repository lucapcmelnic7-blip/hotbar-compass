package dev.luca.deflink.mixin;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.hud.Pings;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.network.PlayerListEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Tab list shows the ping as a number instead of bars. */
@Mixin(PlayerListHud.class)
public class PlayerListHudMixin {
	@Inject(method = "renderLatencyIcon", at = @At("HEAD"), cancellable = true, require = 0)
	private void deflink$number(DrawContext ctx, int width, int x, int y, PlayerListEntry entry, CallbackInfo ci) {
		Config c = Config.get();
		if (!c.showPings || c.panicHidden) return;
		Pings.small(ctx, entry.getLatency(), x + width - 1, y + 2);
		ci.cancel();
	}
}
