package dev.luca.deflink.mixin;

import dev.luca.deflink.team.ChestFinder;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The item you searched for glows in the chest you open. */
@Mixin(HandledScreen.class)
public class HandledScreenMixin {
	@Inject(method = "drawSlot", at = @At("HEAD"), require = 0)
	private void deflink$found(DrawContext ctx, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
		if (ChestFinder.item.isEmpty() || !slot.hasStack()) return;
		if (!Registries.ITEM.getId(slot.getStack().getItem()).toString().equals(ChestFinder.item)) return;
		int a = 70 + (int) (50 * Math.sin(System.currentTimeMillis() / 220.0));
		ctx.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, a << 24 | 0xFFD24A);
	}
}
