package dev.luca.deflink.mixin;

import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Lets the wardrobe draw your player turned any way (Minecraft's helper for this is private). */
@Mixin(InventoryScreen.class)
public interface InventoryScreenInvoker {
	@Invoker("drawEntity")
	static EntityRenderState deflink$renderState(LivingEntity entity) {
		throw new AssertionError();
	}
}
