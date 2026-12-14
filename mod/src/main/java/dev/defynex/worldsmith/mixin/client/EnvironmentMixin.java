package dev.defynex.worldsmith.mixin.client;

import dev.defynex.worldsmith.client.ClientEnv;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.WeightedAttributeList;
import net.minecraft.world.attribute.WorldEnvironmentAttributeAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every sky, fog, cloud and particle value the client reads goes through here; Worldsmith swaps in the dimension's own. */
@Mixin(WorldEnvironmentAttributeAccess.class)
public abstract class EnvironmentMixin {
	@Inject(method = "getAttributeValue(Lnet/minecraft/world/attribute/EnvironmentAttribute;)Ljava/lang/Object;", at = @At("HEAD"), cancellable = true)
	private void worldsmith$value(EnvironmentAttribute<?> attribute, CallbackInfoReturnable<Object> cir) {
		Object v = ClientEnv.override(attribute);
		if (v != null) cir.setReturnValue(v);
	}

	@Inject(method = "getAttributeValue(Lnet/minecraft/world/attribute/EnvironmentAttribute;Lnet/minecraft/util/math/Vec3d;Lnet/minecraft/world/attribute/WeightedAttributeList;)Ljava/lang/Object;", at = @At("HEAD"), cancellable = true)
	private void worldsmith$valueAt(EnvironmentAttribute<?> attribute, Vec3d pos, WeightedAttributeList pool, CallbackInfoReturnable<Object> cir) {
		Object v = ClientEnv.override(attribute);
		if (v != null) cir.setReturnValue(v);
	}
}
